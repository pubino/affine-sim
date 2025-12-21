package affine_animate;

import java.awt.*;
import java.awt.event.*;
import java.applet.*;
import java.awt.image.*;
import java.util.*;
import java.io.*;
import java.net.*;
import java.text.*;

import myutil.*;
import myutil.Format;

public class Affine extends Applet implements ActionListener
{	
    Button solveButton, stopButton;
    TextField STEPLEN;
    Choice FILENAME;
    TextField STRENGTH;
    URL codebase;

    AffineCanvas ac;

        public static void main(String[] args) {
                new AppletFrame(new Affine(), 620, 800);
        }

    public void init()
    {
	try {
	    codebase = getCodeBase();
	} catch (NullPointerException e) {
	    codebase = null;  // Running standalone
	}
        setLayout(new FlowLayout(FlowLayout.LEFT));
        setBackground(Color.gray);

        STEPLEN = new TextField("0.9", 5);
	STRENGTH = new TextField("10.0", 5);
	FILENAME = new Choice();
	FILENAME.setFont(new Font("Helvetica", Font.BOLD,12));
	FILENAME.addItem("house.data");
	FILENAME.addItem("struct1.data");
	FILENAME.addItem("struct6.data");
	FILENAME.addItem("struct6a.data");
	FILENAME.addItem("struct8.data");
	FILENAME.addItem("bridge.data");
	FILENAME.addItem("bridge2.data");
	FILENAME.addItem("bridge3.data");

        GridPanel gp = new GridPanel();

        gp.add(new Label("Step Length:"), 1,1); gp.add(STEPLEN, 2,1);
        gp.add(new Label("Strength:"), 3,1); gp.add(STRENGTH, 4,1);
        gp.add(new Label("File Name:"), 5,1); gp.add(FILENAME, 6,1);
        gp.add(solveButton = new Button("Solve"),1,2);
        gp.add(stopButton = new Button("Stop"), 2,2);
        add(gp);

	solveButton.addActionListener(this);
	stopButton.addActionListener(this);

        ac = new AffineCanvas(this);
        add(ac);
        ac.setSize(600,600);
        validate();
        setVisible(true);
    }

    public void stop()
    {
	ac.stop();
    }

    public void actionPerformed(ActionEvent e)
    {
	    double steplen, strength;
	    String filename;
	    if (e.getSource() == solveButton) {
		ac.stop();
    		ac.start();
            } else if (e.getSource() == stopButton) { 
    		ac.stop();
            }
    }
}

class AffineCanvas extends Canvas implements Runnable
{
    int nmembers, njoints;
    int[] endpt1, endpt2;
    double[] xcoord, ycoord, force;
    double[] obj;     /* objective in LP                       */
    double radius;
    double steplen;
    double strength;
    double objval;

    String filename;

    int   m;          /* number of balance equations = 2*njoints - 3   */
    int   n; 	 /* number of variables = 2*nmembers      */
    int   nz;         /* number of nonzeros in const. matrix   */
    int[] ia;         /* row indices of sparse matrix          */
    int[] ka;         /* new column pointers for sparse matrix */
    int   load_joint;

    double[] a;       /* data values in sparse matrix          */
    double[] rhs;     /* right-hand side in LP                 */
    double   xload;   /* x comp of load on designated joint    */
    double   yload;   /* y comp of load on designated joint    */
    double   wt;      /* minimum weight                        */

    Affine parent;
    int paint_flag=0;
    Graphics g;

    URL codebase;

    public AffineCanvas(Affine parent)
    {
	this.parent = parent;
	paint_flag=0;
    }

    private volatile Thread animate;
    private boolean ginited=false;

    public void start()
    {
	steplen = SL.atof(parent.STEPLEN.getText());
	strength = SL.atof(parent.STRENGTH.getText());
	filename = parent.FILENAME.getSelectedItem();
	codebase = parent.codebase;
	System.out.println("codebase = "+codebase);

        genprob(steplen, strength, filename);

	animate = new Thread( this );
	animate.start();
    }

    public void stop()
    {
	    System.out.println("stopping");
            if (animate != null) {
                animate = null;
            }
    }

    public void run()
    {
       int   i, j, k;    /* loop indices                          */
       int   i1, i2, jj;

       /*******************************************************************
       *   Solve LP
       *******************************************************************/

       affine_scaling(m,n,nz,ia,ka,a,rhs,obj,force);

       /*******************************************************************
       *   Compute total weight
       *******************************************************************/

       wt = 0.0;
       for (jj=0; jj<n; jj++) {
          wt += obj[jj]*force[jj];
       }
       System.out.println("Minimum Weight = "+Format.floating(12,5,wt));
       System.out.println("");

       /*******************************************************************
       *   Compress solution
       *******************************************************************/

       /*
       jj = 0;
       for (j=0; j<nmembers; j++) {
          if ( force[jj] > 1.0e-3 && force[jj+1] > 1.0e-3 ) {
	     System.out.println(
		 "posible error: force["+
		 jj+"] = "+
		 force[jj]+", force["+
		 (jj+1)+"] = "+
		 force[jj+1]); 
          }
          force[j] = force[jj] - force[jj+1];
          obj[j]   = obj[jj];
          jj += 2;
       }
       */
    
       /*******************************************************************
       *   Print solution
       *******************************************************************/

       if (nz < NZ) {
          for (j=0; j<nmembers; j++) {
             System.out.println(
		 "force["+
		 Format.floating(3,0,endpt1[j])+"]["+
		 Format.floating(3,0,endpt2[j])+"] = "+
		 Format.floating(10,5,force[2*j]-force[2*j+1]));
          }
       }
       animate = null;
    }

    public void paint (Graphics g) 
    {
      int i;
      if (paint_flag == 1) {

	g = getGraphics();
	GL.ginit(g, getSize().width, getSize().height, this, true);
	radius = setup_display(njoints,nmembers,xcoord,ycoord,obj);

	GL.color(Color.black);
	GL.clear();

        draw_arcs ( nmembers,endpt1,endpt2,xcoord,ycoord,force,100 );
        draw_nodes( njoints, xcoord, ycoord, radius );
	GL.color(Color.yellow);
        for (i=2; i<njoints; i++) {
           if ( rhs[ i-2 ] != 0.0 || rhs[ njoints+i-4 ] != 0.0 ) {
              draw_node ( xcoord, ycoord, i, radius );
           }
        }
        GL.color(Color.magenta); draw_node ( xcoord, ycoord, 0, radius );
        GL.color(Color.magenta); draw_node ( xcoord, ycoord, 1, radius );
        GL.swapbuffers();
      } else
      if (paint_flag == 2) {
	GL.color(Color.black);  GL.clear();
	draw_arcs(nmembers, endpt1, endpt2, xcoord, ycoord, force, strength);
	GL.color(Color.yellow);  
	for (i=2; i<njoints; i++) {
	  if ( rhs[ i-2 ] != 0.0 || rhs[ njoints+i-4 ] != 0.0 ) {
	    draw_node ( xcoord, ycoord, i, radius );
	  }
	}
	GL.color(Color.magenta); draw_node ( xcoord, ycoord, 0, radius );
	GL.color(Color.magenta); draw_node ( xcoord, ycoord, 1, radius );
	GL.color(Color.white);
	GL.drawString(Format.floating(10,3,objval),0,0,"LEFT","BOTTOM");
        GL.swapbuffers();
      }
    }

    static final double EPSILON = 1.0e-7;
    static final double EPSSOL = 1.0e-5;
    static final int NOREORD = 0;
    static final int MD  = 1;
    static final int MLF = 2;
    static final int NZ = 80;     /* threshold for printing details        */
    static final double MARGIN = 0.25;/* % tolerance in window coordinates */
    static final double BIGM = 999999.99;     /* a large value             */

    double MAX(double x,double y) {return x > y ? x : y;}
    double MIN(double x,double y) {return x > y ? y : x;}
    double ABS(double x)          {return x > 0 ? x : -x;}

    /**********************************************************************
    *                     Set Up Problem
    **********************************************************************/

    void genprob(double steplen, double strength, String filename)
    {
       int   i, j, k;    /* loop indices                          */
       int   i1, i2, jj;

       this.steplen = steplen;
       this.strength = strength;

       /*******************************************************************
       *   First read in the x and y coords for each joint
       *******************************************************************/

       DataInputStream in;
       try {
           // Try loading from classpath first (for JAR deployment)
           InputStream is = getClass().getResourceAsStream("/affine_animate/" + filename);
           if (is == null) {
               // Fall back to URL loading (for applet deployment)
               URL url = new URL(codebase + "affine_animate/" + filename);
               is = url.openStream();
           }
           in = new DataInputStream(is);
       }
       catch (Exception e) {
            System.err.println("File not found: " + filename);
            return;
       }

       njoints = FileIO.readInt(in);
       xcoord = new double[njoints];
       ycoord = new double[njoints];

       for ( i=0; i<njoints; i++ ) {
	  xcoord[i] = FileIO.readDouble(in);
	  ycoord[i] = FileIO.readDouble(in);
       }
         
       /*******************************************************************
       *   Then read in the two endpoints of each member.
       *
       *   Note: It would be smart to hash each endpoint pair and check 
       *         for duplicates as pairs are read in, but we leave this
       *         to future improvements.
       *******************************************************************/

       nmembers = FileIO.readInt(in);
       endpt1 = new int[nmembers];
       endpt2 = new int[nmembers];

       for ( j=0; j<nmembers; j++ ) {
          endpt1[j] = FileIO.readInt(in);
          endpt2[j] = FileIO.readInt(in);
       }

       /*******************************************************************
       *   Initialize size of LP
       *******************************************************************/

       m  = 2*njoints-4;
       n  = 2*nmembers;
       nz = 4*n;             /* This is over-kill. Will tighten up later */
    
       /*******************************************************************
       *   If data set is small, echo input
       *******************************************************************/
    
       if (nz<NZ) {
          System.out.println("Joints:");
          System.out.println("   i    xcoord   ycoord");
          for ( i=0; i<njoints; i++ ) {
             System.out.println(
		 Format.floating(4,0,i)+" "+
		 Format.floating(7,3,xcoord[i])+" "+
		 Format.floating(7,3,ycoord[i]));
          }
          System.out.println("Members:");
          System.out.println("   endpt1   endpt2");
          for ( j=0; j<nmembers; j++ ) {
             System.out.println(
		 Format.floating(6,0,endpt1[j])+" "+
		 Format.floating(8,0,endpt2[j]));
          }
       }

       /*******************************************************************
       *   Initialize right hand size of LP
       *******************************************************************/

       rhs = new double[m];
       for (i=0; i<m; i++) {rhs[i] = 0;}
       if (nz<NZ) System.out.println("Load:");

       int nloads = FileIO.readInt(in);
       for (i=0; i<nloads; i++) {
	  load_joint = FileIO.readInt(in);
	  xload = FileIO.readDouble(in);
	  yload = FileIO.readDouble(in);
          rhs[ load_joint-2 ]         = -xload;
          rhs[ njoints+load_joint-4 ] = -yload;
          if (nz<NZ) System.out.println(
			 " ("+Format.floating(10,5,xload)+
			 ", "+Format.floating(10,5,yload)+
			 ") on joint "+Format.floating(5,0,load_joint));
       }
    
       /*******************************************************************
       *   Initialize objective
       *******************************************************************/

       obj = new double[n];
       jj = 0;
       for ( j=0; j<nmembers; j++ ) {
          i1 = endpt1[j];
          i2 = endpt2[j];
          obj[jj] = Math.sqrt(
		      sq( xcoord[i1]-xcoord[i2] ) + 
		      sq( ycoord[i1]-ycoord[i2] )
		      );
          obj[jj+1] = obj[jj];
          jj += 2;
       }

       /*******************************************************************
       *   Allocate space for constraint matrix
       *******************************************************************/
    
       ka = new int[n+1];
       ia = new int[nz];
        a = new double[nz];
    
       /*******************************************************************
       *   Initialize constraint matrix
       *******************************************************************/
    
       k = 0;
       ka[0] = 0;
       jj = 0;
       for ( j=0; j<nmembers; j++ ) {
        i1 = endpt1[j];
        i2 = endpt2[j];
    
        if(i1>1){ia[k]=i1-2;        a[k]= (xcoord[i2]-xcoord[i1])/obj[jj];k++;}
        if(i2>1){ia[k]=i2-2;        a[k]= (xcoord[i1]-xcoord[i2])/obj[jj];k++;}
        if(i1>1){ia[k]=i1+njoints-4;a[k]= (ycoord[i2]-ycoord[i1])/obj[jj];k++;}
        if(i2>1){ia[k]=i2+njoints-4;a[k]= (ycoord[i1]-ycoord[i2])/obj[jj];k++;}
        jj ++;
        ka[jj] = k;
    
        if(i1>1){ia[k]=i1-2;        a[k]= -(xcoord[i2]-xcoord[i1])/obj[jj];k++;}
        if(i2>1){ia[k]=i2-2;        a[k]= -(xcoord[i1]-xcoord[i2])/obj[jj];k++;}
        if(i1>1){ia[k]=i1+njoints-4;a[k]= -(ycoord[i2]-ycoord[i1])/obj[jj];k++;}
        if(i2>1){ia[k]=i2+njoints-4;a[k]= -(ycoord[i1]-ycoord[i2])/obj[jj];k++;}
        jj ++;
        ka[jj] = k;
       }
       nz = ka[jj];

       a  = (double[] ) Memory.alloc(a, nz);
       ia = (int[] )    Memory.alloc(ia, nz);
    
       /*******************************************************************
       *   Check LP if problem is small
       *******************************************************************/

       if (nz < NZ) {
          System.out.println("A matrix:");
          for (jj=0; jj<n; jj++) {
             for (k=ka[jj]; k<ka[jj+1]; k++) {
	        System.out.println("  a["+
		    Format.floating(3,0,ia[k])+"]["+
		    Format.floating(3,0,jj)+"] = "+
		    Format.floating(12,5,a[k]));
             }
          }
          System.out.println("rhs:");
          for (i=0; i<m; i++) { System.out.println( "  "+rhs[i]); }
          System.out.println("obj:");
          for (jj=0; jj<n; jj++) { System.out.println( "  "+obj[jj]); }
       }

       /*******************************************************************
       *   Allocation storage for solution vector
       *******************************************************************/

       force = new double[n];
       for (j=0; j<n; j++) {force[j] = 0;}

       /*******************************************************************
       *   Set up graphics window
       *******************************************************************/

       radius = setup_display( njoints, nmembers, xcoord, ycoord, obj );

       /*******************************************************************
       *   Display all possibilities
       *******************************************************************/

       for (j=0; j<nmembers; j++) {
          force[2*j] = 1.0;
       }

       paint_flag = 1;
       paint(g);
    }

    /**********************************************************************
    *                      Draw the Load
    **********************************************************************/

    void draw_node ( 
       double[] x, 
       double[] y, 
       int    load_joint, 
       double radius 
    )
    {
       GL.circf( x[load_joint], y[load_joint], radius );
    }

    /**********************************************************************
    *                      Draw the Joints
    **********************************************************************/

    void draw_nodes( 
       int njoints, 
       double[] x, 
       double[] y, 
       double radius 
    )
    {
       int i;
    
       GL.color(Color.blue);
       for (i=0; i<njoints; i++) {
          GL.circf( x[i], y[i], radius );
       }
    }
    
    /**********************************************************************
    *            Draw the members with the correct thickness
    **********************************************************************/
    
    void draw_arcs ( 
       int nmembers, 
       int[] endpt1, 
       int[] endpt2, 
       double[] x, 
       double[] y, 
       double[] force,
       double strength
    )
    {
       int i1, i2, j, color_indx;
       double wid, max_wid, tot_force;
    
       max_wid=0.0;
       for (j=0; j<nmembers; j++) {
          if ( ABS(force[2*j] - force[2*j+1]) > max_wid ) 
	     max_wid = ABS(force[2*j] - force[2*j+1]);
       }
       max_wid = Math.sqrt(max_wid);
    
       for (j=0; j<nmembers; j++) {
          tot_force = ABS(force[2*j] + force[2*j+1]);
          wid = Math.sqrt( tot_force )/(strength*max_wid);
          if ( tot_force  > 1.0e-3) { 
	     color_indx = (int) (255*force[2*j]/tot_force);
	     if (color_indx > 255) {System.out.println("color = "+color_indx);}
	     if (color_indx <   0) {System.out.println("color = "+color_indx);}
	     GL.color(new Color(255 - color_indx, color_indx, 0));
    
             // GL.linewidth( wid );
             i1 = endpt1[j];
             i2 = endpt2[j];

	     double tx = x[i1];
	     double ty = y[i1];
	     double hx = x[i2];
	     double hy = y[i2];
	     double dx = hx-tx;
	     double dy = hy-ty;
	     double len = Math.sqrt(dx*dx + dy*dy);
	     dx = wid*dx/len;
	     dy = wid*dy/len;

	     GL.pmv2(tx-dy,ty+dx);
	     GL.pdr2(tx+dy,ty-dx);
	     GL.pdr2(hx+dy,hy-dx);
	     GL.pdr2(hx-dy,hy+dx);
	     GL.pclos();
          } 
       }
    }
    
    /**********************************************************************
    *                     Set Up Display
    **********************************************************************/
    
    double setup_display( 
       int njoints,
       int nmembers, 
       double[] x,
       double[] y,
       double[] len
    )
    {
       int i, j;
       double left, right, down, up;		/* margins */
       double hsize, vsize;			/* window coordinates */
       double min_len;
    
       left  =  BIGM;
       right = -BIGM;
       down  =  BIGM;
       up    = -BIGM;
       for (i=0; i<njoints; i++) {
          if (x[i] < left ) left  = x[i];
          if (x[i] > right) right = x[i];
          if (y[i] < down ) down  = y[i];
          if (y[i] > up   ) up    = y[i];
       }
    
       hsize = vsize = (1+MARGIN)*MAX(right-left, up-down);
       if ( hsize <= 0.0 || vsize <= 0.0 ) {
	  System.err.println("Error in setting window dimensions");
       }
       left  = (left+right-hsize)/2;
       right = left + hsize;
       down  = (up+down-vsize)/2;
       up    = down + vsize;

       GL.ortho2( left, right, down, up );
    
       min_len = BIGM;
       for (j=0; j<nmembers; j++) {
          if (len[j] < min_len) min_len = len[j];
       }
       return 0.10 * min_len;
    }

    /**********************************************************************
    *                     Compute the Square of a double
    **********************************************************************/

    double sq( double x) { return x*x; }

    void affine_scaling(
        int m_orig,
        int n_orig,
        int nz_orig,
        int[] ia_orig,
        int[] ka_orig,
        double[] a_orig,
        double[] b_orig,
        double[] c_orig,
        double[] x_final
    )
    {
        int     i, j, k, l, m, n, nz, v=1;

	int[]	ia, ka, iat, kat;

        double 	alphap=1.0, old_obj, bmax, cmax;

        double[]  dwork, x, dx, y, b, c, a, at, d2, rho;

	m = m_orig; 
	n = n_orig;
	nz = nz_orig;

        if (v==1){ System.out.println(" m: "+Format.floating(6,0,m)
			             +" n: "+Format.floating(8,0,n)
			             +" nz: "+Format.floating(10,0,nz)); }

        /*---------------------------------------------------------+
        | allocate storage.                                       */

	ia = new int[nz+m];
	ka = new int[n+1+m];
	iat = new int[nz+m];
	kat = new int[m+1];

	x = new double[n+m];
	b = new double[m];
	c = new double[n+m];

	dwork = new double[n+m];
	dx    = new double[n+m];
	y     = new double[m];
	at    = new double[nz+m];
	a     = new double[nz+m];
	d2    = new double[n+m];
	rho   = new double[m];

	for (j=0; j<n; j++) c[j] = c_orig[j];
	for (i=0; i<m; i++) b[i] = b_orig[i];
	for (j=0; j<n; j++) {
		for (k=ka_orig[j]; k<ka_orig[j+1]; k++) {
			 a[k] =  a_orig[k];
			ia[k] = ia_orig[k];
		}
		ka[j] = ka_orig[j];
	}
	ka[n] = ka_orig[n];


	bmax = 0.0; cmax = 0.0;
	for (i=0; i<m; i++) bmax = MAX( bmax, ABS( b[i] ) );
	for (j=0; j<n; j++) cmax = MAX( cmax, ABS( c[j] ) );

        /*------------------------------------------------------+
        | initialize x                                         */

	for (j=0; j<n; j++) x[j] = bmax;

	/*----------------------------------------------+
	| calculate residual  rho   = b - Ax           */

	smx(m,n,a,ka,ia,x,rho);
	for ( i=0; i<m; i++ ) rho[i] = b[i] - rho[i];

	/*----------------------------------------------+
	| append diag( rho ) to A matrix and            |
	| expand c[] and x[] appropriately             */

	for (i=0; i<m; i++) {
		ka[n+i] = nz;
		a [nz] = rho[i];
		ia[nz] = i;
		nz++;
	}
	ka[n+m] = nz;
	for (j=n; j<n+m; j++) c[j] = 100*cmax;
	for (j=n; j<n+m; j++) x[j] = 1.0;
	n = n+m;
	
        /*---------------------------------------------------------+
        |                                t    t                    |
        | initialize arrays containing  A , AA                     |
        |                                                         */

        atnum(m,n,ka,ia,a,kat,iat,at);

	inv_sym( m, n, ka, ia, kat, iat, v);

        /*------------------------------------------------------+
        | beginning of main loop                               */

	objval = 1.0e+30;  /* HUGE */

        do {
	        Thread thisThread = Thread.currentThread();
		if (animate == thisThread) {
		    try {
			thisThread.sleep(0);
		    } catch (InterruptedException e) {}
		} else {return;}

		/************************************************
		*   Display Minimum Weight Structure
		************************************************/

		for (j=0; j<n-m; j++) x_final[j] = x[j];
		paint_flag = 2;
	        paint(g);

                /*----------------------------------------------+
                | print statistics                             */
  
		if (v>0) {
			System.out.println(" obj value = "
					  +Format.floating(16,9,objval));
		}

                /*----------------------------------------------+
		| diagonal matrix D^2 = diag(x)^2              */

		for ( j=0; j<n; j++ ) d2[j] = x[j]*x[j];

                /*----------------------------------------------+
                |               2 t -1                          |
                | calculate  (AD A )                            |
                |                                              */

		inv_num(m, ka, ia, a, d2, kat, iat, at, v);  

                /*----------------------------------------------+
                |                           2 t -1  2           |
                | compute step direction (AD A )  AD c         */

		for (j=0; j<n; j++) dwork[j] = d2[j]*c[j];
		smx(m,n,a,ka,ia,dwork,y);
		solve(m,y);

                /*----------------------------------------------+
                | compute dx.                                  */

		smx(n,m,at,kat,iat,y,dwork);
		for (j=0; j<n; j++) {
			dx[j] = d2[j]*(c[j] - dwork[j]);
		}

                /*----------------------------------------------+
                | compute alphap.                              */

		alphap = 0.0e0;
		for (j=0; j<n; j++) {
			if ( alphap < dx[j]/x[j] ) 
				alphap = dx[j]/x[j]; 
		}
		alphap = alphap/steplen;

                /*----------------------------------------------+
		| step to new interior point                   */

		for (j=0; j<n; j++)  x[j] = x[j] - dx[j]/alphap;

                /*----------------------------------------------+
		| calculate new objective function value       */

		old_obj = objval;
                objval = dotprod(c, x, n); 

		try { Thread.sleep( 10 ); }
		catch ( InterruptedException e ){};

        } while ( (old_obj - objval)/(objval + 1.0) > EPSILON );

	for (j=n-m; j<n; j++) {
		if (x[j] > EPSILON) {
		    System.out.println("not all artificial variables are zero");
		    break;
		}
	}

    }

    double dotprod(               /* inner product between n-vectors x and y */
	double[] x,
	double[] y,
	int n
    )	     
    {
	int i; 
	double dotprod=0.0e0;

	for (i=0; i<n; i++) dotprod += x[i]*y[i];

	return (dotprod);
    }

    void smx(                     /* y = sparse matrix (a,ka,ia) times x */
	int m,
	int n,
	double[] a,
	int[] ka,
	int[] ia,
	double[] x,
	double[] y
    )    
    {
	int i,j,k;

	for (i=0; i<m; i++) y[i] = 0.0e0;
	for (j=0; j<n; j++) 
		for (k=ka[j]; k<ka[j+1]; k++)
			y[ia[k]] += a[k]*x[j];
    }

    void atnum(                   /* (kat,iat,at) = transpose of (ka,ia,a) */
	int m,
	int n,
	int[] ka,
	int[] ia,
	double[] a,      
	int[] kat,
	int[] iat,
	double[] at
    )  
    {
        int i,j,k,row,addr;
	int[] iwork;

	iwork = new int[m];
	for (i=0; i<m; i++) {iwork[i] = 0;}

	for (k=0; k<ka[n]; k++) {
		row = ia[k];
		iwork[row]++;
	}
	kat[0] = 0;
	for (i=0; i<m; i++) {
		kat[i+1] = kat[i] + iwork[i];
		iwork[i] = 0;
	}
	for (j=0; j<n; j++) {
		for (k=ka[j]; k<ka[j+1]; k++) {
			row = ia[k];
			addr = kat[row] +iwork[row];
			iwork[row]++;
			iat[addr] = j;
			at[addr]  = a[k];
		}
	}
    }

    static	int[] 	 kaat, iaat, perm, iperm;
    static 	boolean[] mark;
    static	double[] aat, aatd;

    void inv_sym(int m, int n, int[] ka, int[] ia, int[] kat, int[] iat, int v)
    {
	int 	kk, tag, lf, deg, nbr_deg, nbr, nbr2, nbr3;

	int    i, k, kkk, row, col, node, i2, ii, iii, cnt, 
		nz, ni, nd, aatnz, lnz, 
		memfree=0, heapnum, cur, method=MLF;

	int[][] nbrs;
	int[] degree, spc, locfil, iwork, iwork2;
	int[]	node_nbrs, nbr_nbrs, dst, hkey, heap, iheap;

	double 	 nadat, narth;

        /*---------------------------------------------------------+
        | allocate space for perm and iperm.                      */

	perm  = new int[m];
	iperm = new int[m];

        /*---------------------------------------------------------+
        | allocate space for work arrays.                         */

	degree  = new int[m];
	dst     = new int[m];
	spc     = new int[m];
	locfil  = new int[m];
	hkey    = new int[m];
	heap    = new int[m+1];
	iheap   = new int[m];
	iwork   = new int[m];
	iwork2  = new int[m];

        /*---------------------------------------------------------+
        | count number of neighbors for each node in the graph     |
	| of AAt                                                  */

	for (i=0; i<m; i++) { iwork[i] = -1; degree[i] = 0; }
	for (i=0; i<m; i++) {
		for (k=kat[i]; k<kat[i+1]; k++) {
			col = iat[k];
			for (kk=ka[col]; kk<ka[col+1]; kk++) {
				row = ia[kk];
				if (row > i)
					if (iwork[row] < i) {
						iwork[row] = i;

						degree[i]++;
						degree[row]++;
					}
			}
		}
	}

        /*---------------------------------------------------------+
        | calculate the number of nonzeros in AAt.                */

	aatnz = 0;
	for (i=0; i<m; i++) aatnz += degree[i];
	aatnz = aatnz/2;
	lnz   = aatnz;

        /*---------------------------------------------------------+
        | allocate enough space to store AAt (without any fillin) */

	kaat = new int[m+1];
	iaat = new int[aatnz];

	nbrs = new int[m][];
	for (i=0; i<m; i++) {
		spc[i] = degree[i];
		nbrs[i] = new int[spc[i]];
	}

        /*---------------------------------------------------------+
        | initialize nbrs to contain the adjacency structure of    |
	| AAt.                                                    */

	for (i=0; i<m; i++) { iwork[i] = -1; degree[i] = 0; }
	for (i=0; i<m; i++) {
	    for (k=kat[i]; k<kat[i+1]; k++) {
		col = iat[k];
		for (kk=ka[col]; kk<ka[col+1]; kk++) {
		    row = ia[kk];
		    if (row > i)
			    if (iwork[row] < i) {
				iwork[row] = i;

				nbrs[row][degree[row]] = i;
				degree[row]++;

				nbrs[i][degree[i]] = row;
				degree[i]++;
			    }
		}
	    }
	}

        /*---------------------------------------------------------+
        | miscellaneous initializations.                          */

	for (i=0; i<m; i++) { iperm[i] = -1; iwork[i] = 0; iwork2[i] = -1; }

	tag = 0; nz = 0; i = 0; kaat[0] = 0;

	/*---------------------------------------------------------+
	|  compute local fill for each node			  */

	if (method == MLF) {
	    for (node=0; node<m; node++) {
		deg = degree[node];
		lf = 0;
		node_nbrs = nbrs[node];
		for (k=0; k<deg; k++) {
                    nbr = node_nbrs[k];
                    nbr_nbrs = nbrs[nbr];
                    nbr_deg  = degree[nbr];
                    tag++;
                    for (kk=0; kk<nbr_deg; kk++) {
			iwork[nbr_nbrs[kk]] = tag;
                    }
                    for (kk=k+1; kk<deg; kk++) {
			if (iwork[node_nbrs[kk]] != tag) lf++;
                    }
		}
		locfil[node] = lf;
	    }
	}

        /*---------------------------------------------------------+
        | hkey encodes the tie-breaking rule - currently the rule  |
	| is somewhat random.  to make it first occuring minimum,  |
	| change the formula to:                                   |
	|       hkey[node] = degree[node]*m + node;                |
	| warning: with this definition of hkey, there is the      |
	| possibility of integer overflow on moderately large      |
	| problems.                                                |
	|                                                         */

	for (node=0; node<m; node++) {
	    if (method == MLF)	hkey[node] = locfil[node];
	    else 
	    if (method == MD)	hkey[node] = degree[node];
	    else
				hkey[node] = node;
	}

        /*---------------------------------------------------------+
        | set up heap structure for quickly accessing minimum.    */

	heapnum = m;
	for (node=m-1; node>=0; node--) {
		cur = node+1;
		iheap[node] = cur;
		heap[cur] = node;
		hfall( heapnum, hkey, iheap, heap, cur );
	}

        /*---------------------------------------------------------+
        | the min degree ordering loop                             |
	| (modified to perform mass elimination of                 |
	| indistinguishable nodes).                               */

	while (i<m) {

		/* compute min degree and find node achieving the min */

		node = heap[1];
		deg = degree[node];

		/* mark nodes for elimination: the min degree node 
		   and any node 'indistinguishable' from it */

		perm[i] = node;
		iperm[node] = i;

		nd = 0;
		i2 = i+1;
		node_nbrs = nbrs[node];
		for (k=0; k<deg; k++) iperm[node_nbrs[k]] = i;
		for (k=0; k<deg; k++) {
			nbr = node_nbrs[k];
			if (degree[nbr] == deg) {
				nbr_nbrs = nbrs[nbr];
				for (kk=0; kk<deg; kk++) 
					if (iperm[nbr_nbrs[kk]] < i) break;
				if (kk == deg) {	
					perm[i2] = nbr;
					iperm[nbr] = i2;
					i2++;
				} else {
					dst[nd] = nbr; nd++;
				}
			} else {
				dst[nd] = nbr; nd++;
			}
		}

		/* reallocate space for iaat as necessary */

		ni = i2-i-1;	/* number of indistinguishable nodes */

		cnt = nz + ( deg*(deg+1) - (deg-ni-1)*(deg-ni) )/2;
		if (cnt > lnz) {
		    iaat = (int[] ) Memory.alloc(iaat, cnt);
		    lnz = cnt;
		}

		/* copy adjacency lists in iaat, kaat */

		for (ii=i; ii<i2; ii++) {
			kaat[ii+1] = kaat[ii] + deg;

			for (iii=ii+1; iii<i2; iii++) {
				iaat[nz] = perm[iii];
				nz++;
			}
			for (k=0; k<nd; k++) {
				iaat[nz] = dst[k];
				nz++;
			}
			deg--; 
		}

		/* decrement degrees for each distinguishable
		   neighbor of 'node' corresponding to the removal of
		   'node' and the indistinguishable neighbors */

		ni = i2-i;	/* number of indistinguishable nodes */

		node = perm[i];
		for (k=0; k<nd; k++) {
			nbr = dst[k];
			nbr_nbrs = nbrs[nbr];
			degree[nbr]--;
			nbr_deg = degree[nbr];
			for (kk=0; nbr_nbrs[kk] != node; kk++) ;
			for ( ; kk<nbr_deg; kk++)
				nbr_nbrs[kk] = nbr_nbrs[kk+1]; 
		}
		if (i2 > i+1) {
		    for (k=0; k<nd; k++) {
			nbr = dst[k];
			nbr_nbrs = nbrs[nbr];
			nbr_deg  = degree[nbr];
			cnt = 0;
			for (kk=0; kk<nbr_deg; kk++) {
				if (iperm[nbr_nbrs[kk]] > i) 
					cnt++;
				else  	
					nbr_nbrs[kk-cnt] = nbr_nbrs[kk];
			}
			degree[nbr] -= cnt;
		    }
		}

		for (ii=i; ii<i2; ii++) {
			int okey;

			node = perm[ii];

			cur = iheap[node];
			okey = hkey[heap[cur]];
			heap[cur] = heap[heapnum];
			iheap[heap[cur]] = cur;
			heapnum--;
			if (okey < hkey[heap[cur]]) 
				hfall(heapnum, hkey, iheap, heap, cur);
			else
				hrise(hkey, iheap, heap, cur);

			memfree += spc[node];  
		}

		/* add links: between each pair of distinguishable 
			      nodes adjacent to min-deg node which don't 
			      already have a link */ 

		if ( method != MLF || locfil[perm[i]] > 0 ) {
		    if (nd > 1) cnt = memfree / (nd*(nd-1));
		    for (k=0; k<nd; k++) { 
			nbr = dst[k]; 
			nbr_deg = degree[nbr];
			nbr_nbrs = nbrs[nbr];
			tag++;
			for (kk=0; kk<nbr_deg; kk++) {
				iwork[nbr_nbrs[kk]] = tag;
			}
			for (kk=k+1; kk<nd; kk++) {
			    nbr2 = dst[kk]; 
			    if (iwork[nbr2]!=tag) {
 				int ne, cnt2;

				if (method == MLF) {
                                  cnt2 = 0;
				  ne = degree[nbr2];
				  for (kkk=0; kkk<ne; kkk++) {
                                    nbr3 = nbrs[nbr2][kkk];
                                    if (iwork[nbr3] == tag) {
                                        locfil[nbr3]--;
                                        hkey[nbr3] = locfil[nbr3];
                                        hrise(hkey, iheap, heap, iheap[nbr3]);
                                        cnt2++;
                                    }
                                  }
                                  locfil[nbr]  += degree[nbr]  - cnt2;
                                  locfil[nbr2] += degree[nbr2] - cnt2;
				}
				
				ne = degree[nbr];
				if (ne >= spc[nbr]) {
				    nbrs[nbr]
					= (int[]) Memory.alloc(nbrs[nbr],
						  spc[nbr]+cnt+1);
				    spc[nbr] += cnt + 1;
				    memfree -= cnt;
				}
				nbrs[nbr][ne] = nbr2;
				degree[nbr]++;
				if (method == MLF) iwork[nbr2] = tag;

				ne = degree[nbr2];
				if (ne >= spc[nbr2]) {
				    nbrs[nbr2]
					= (int[]) Memory.alloc(nbrs[nbr2],
						  spc[nbr2]+cnt+1);
				    spc[nbr2] += cnt + 1;
				    memfree -= cnt;
			        }
				nbrs[nbr2][ne] = nbr;
				degree[nbr2]++;
			    }
			}
		    }
		}

		/* adjust heap */

		for (k=0; k<nd; k++) {
			nbr = dst[k];
			if (method == MLF) {
				locfil[nbr] -= ni*(degree[nbr]-nd+1);
				hkey[nbr] = locfil[nbr];
			} else if (method == MD) {
				hkey[nbr] = degree[nbr];
			} else {
				hkey[nbr] = nbr;
			}
			hrise( hkey, iheap, heap, iheap[nbr] );
			hfall( heapnum, hkey, iheap, heap, iheap[nbr] ); 
		}

		i = i2;
	}

	for (k=0; k<kaat[m]; k++) iaat[k] = iperm[iaat[k]];

	for (i=0; i<m; i++) qksort(iaat, kaat[i], kaat[i+1]-1);

        /*---------------------------------------------------------+
        | calculate and print statistics.                         */

	nadat = 0.0e0;
	for (i=0; i<n; i++) {
		k = ka[i+1]-ka[i];
		nadat += k*k;
	}
	nadat = nadat + 2*ka[n];

	narth = 0.0e0;
	for (i=0; i<m; i++) {
		k = kaat[i+1]-kaat[i];
		narth += (double) k*k;
	}
	narth = narth + 3*kaat[m] + m;

	lnz    = kaat[m];
	if (v > 0) {
		System.out.println(" nonzeros in ADAt        : "
		    +Format.floating(18,0,aatnz));
		System.out.println(" nonzeros in L           : "
		    +Format.floating(18,0,lnz));
		System.out.println(" arith ops to form ADAt  : "
		    +Format.floating(18,0,nadat)); 
		System.out.println(" arith ops to factor ADAt: "
		    +Format.floating(18,0,narth)); 
		System.out.println("");
	}

        /*---------------------------------------------------------+
        | allocate remaining storage.                             */

	aat = new double[lnz];
	aatd = new double[m];
	mark = new boolean[m];
    }

    static int ndep;

    void inv_num(int m, int[]  ka, int[]  ia, double[] a,  double[] d2, 
			int[] kat, int[] iat, double[] at, int v)
    {
	int i;

	/*----------------------------------------------+
	|               2 t        t                    |
	| calculate   AD A   = LD'L                     |
	|                                              */

	adat(m,ka,ia,a,d2,kat,iat,at);
	for (i=0; i<m; i++) mark[i] = true;
	lltnum(m,iaat,kaat,aat,aatd,mark);
	if (v>0 && ndep > 0) {
	    System.out.println("     dependent  rows:    "+ndep);
	}
    }

    boolean solve(int m, double[] y)
    {
	int i;
	boolean consistent = true;
	int k, row;
	double beta;
	double[] dwork;
	double eps;

	dwork = new double[m];

	if (ndep>0) {eps = EPSSOL * maxv(y,m);} else {eps = 0;}
	for (i=0; i<m; i++) dwork[i] = y[i];
	for (i=0; i<m; i++) y[iperm[i]] = dwork[i];

        /*------------------------------------------------------+
        |                                                       |
        |               -1                                      |
        |       y  <-  L  y                                     |
        |                                                      */

	for (i=0; i<m; i++) {
		if (mark[i]) {
			y[i] = y[i]/aatd[i];
			beta = y[i];
			for (k=kaat[i]; k<kaat[i+1]; k++) {
				row = iaat[k];
				y[row] -= aat[k]*beta;
			}
                } else {
                        if ( ABS(y[i]) > EPSSOL ) consistent = false;
		}
	}

        /*------------------------------------------------------+
        |                                                       |
        |                t -1                                   |
        |       y  <-  (L )  y                                  |
        |                                                      */

	for (i=m-1; i>=0; i--) {
		if (mark[i]) {
			beta = y[i];
			for (k=kaat[i]; k<kaat[i+1]; k++) {
				beta -= aat[k]*y[iaat[k]];
			}
			y[i] = beta/aatd[i];
                } else if ( ABS(y[i]) > eps ) {
			consistent = false;
		} else {
			y[i] = 0.0;
		}
	}

	for (i=0; i<m; i++) dwork[i] = y[i];
	for (i=0; i<m; i++) y[perm[i]] = dwork[i];

	return(consistent);
    }

    static void adat(int m, int[] ka,  int[] ia,  double[] a, double[] d2, 
			    int[] kat, int[] iat, double[] at)
    {
	int i, kkk, kk, k, col, row1, row2;
	int[] imark;
	double diag, beta;

	imark = new int[m];

	for (k=0; k<kaat[m]; k++) aat[k] = 0.0e0;

	for (i=0; i<m; i++) {
		row1 = iperm[i];
		diag = 0.0e0;
		for (kkk=kaat[row1]; kkk<kaat[row1+1]; kkk++) 
			imark[iaat[kkk]] = kkk;
		for (k=kat[i]; k<kat[i+1]; k++) {
			col = iat[k];
			beta = at[k]*d2[col];
			diag = diag + at[k]*beta;
			for (kk=ka[col]; kk<ka[col+1]; kk++) {
				row2 = iperm[ia[kk]];
				if (row2 > row1) {
					kkk = imark[row2];
					aat[kkk] += a[kk]*beta;
				}
			}
		}
		aatd[iperm[i]] = diag;
	}
    }

    static void lltnum(int m, int[] iaat, int[] kaat, double[] aat,
	double[] aatd, boolean[] mark)
    {
	 int[]	first, link;
	 int	i, j, newj, k, k_bgn, row;
         int 	kk, k_end;
	 double lij;
	 double[] temp;
	 double diag;

        /*------------------------------------------------------+
        |                            2                          |
        | the input is the matrix  AD A  stored sparsely in     |
        |       kaat,iaat,aat.                                  |
        | the output is the lower triangular matrix  L          |
        |       stored sparsely in  kaat,iaat,aat  and          |
        |       a diagonal matrix  D'  stored in aatd.          |
        |                                                       |
        |         2         t                                   |
        |       AD A  = LD'L                                    |
        |                                                       |
        +------------------------------------------------------*/

        /*------------------------------------------------------+
        | initialize constants                                 */

        ndep=0;

	temp  = new double[m];
	first = new int[m];
	link  = new int[m];
	for (i=0; i<m; i++) {
	    temp[i] = 0;
	    link[i] = -1;
	}

        /*------------------------------------------------------+
        | begin main loop                                      */

	for (i=0; i<m; i++) {
	    diag = 0.0;
	    for (j=link[i]; j != -1; j=newj) {
		newj = link[j];
		k = first[j];
		lij = aat[k];
		diag += lij*lij;
		k_bgn = k+1;
		k_end = kaat[j+1];
		if (k_bgn < k_end) {
		    first[j] = k_bgn;
		    row = iaat[k_bgn];
		    link[j] = link[row];
		    link[row] = j;
		    for (kk=k_bgn; kk<k_end; kk++) 
			temp[iaat[kk]] += lij*aat[kk];
		}
	    }
	    diag = aatd[i] - diag;
	    if (diag <= 0.0) {
		ndep++;
		mark[i] = false;
		diag = 0.0;
	    }
	    diag = Math.sqrt(diag);
	    aatd[i] = diag;
	    k_bgn = kaat[i];
	    k_end = kaat[i+1];
	    if (k_bgn < k_end) {
		first[i] = k_bgn;
		row = iaat[k_bgn];
		link[i] = link[row];
		link[row] = i;
		for (kk=k_bgn; kk<k_end; kk++) {
		    row = iaat[kk];
		    if (mark[i]) 
			    aat[kk] = (aat[kk] - temp[row])/diag;
		    else
			    aat[kk] = 0.0;
		    temp[row] = 0.0;
		}
	    }
	}
    }

    /*  *** qksort: sort v[left]...v[right] into increasing order ***
	    reference: The C Programming Language,
		       Kernighan and Ritchie
		       2nd. edition, page 87.  */

    static void qksort(int[] v, int left, int right)
    {
	int i, last;

	if (left >= right) return;   /* do nothing if array contains
                                        fewer than two elements */

	swap(v, left, (left + right)/2);	/* move partition elem */
	last = left;				/* to v[left] */
	for (i = left+1; i <= right; i++)	/* partition */
            if (v[i] < v[left])
		swap(v, ++last, i);
	swap(v, left, last);			/* restore partition elem */
	qksort(v, left, last-1);
	qksort(v, last+1, right);
    }

    /*  *** swap: interchange v[i] and v[j] */

    static void swap(int[] v, int i, int j)
    {
	int temp;

	temp = v[i];
	v[i] = v[j];
	v[j] = temp;
    }

    static void hfall(int heapnum, int[] key, int[] iheap, int[] heap, int cur)
    {
	int child;

	child = 2*cur;
	while (child <= heapnum) {
		if (child < heapnum &&
		    key[heap[child+1]] < key[heap[child]])
			child++;
		if (key[heap[cur]] > key[heap[child]]) {
			swap(heap, cur, child);
			swap(iheap, heap[cur], heap[child]);
			cur = child;
			child = 2*cur;
		} else
			break;
	}
    }

    static void hrise(int[] key, int[] iheap, int[] heap, int cur)
    {
	int parent;

	parent = cur/2;
	while (parent > 0) {
		if (key[heap[parent]] > key[heap[cur]]) {
			swap(heap, cur, parent);
			swap(iheap, heap[cur], heap[parent]);
			cur = parent;
			parent = cur/2;
		} else
			break;
	}
    }

    static void hcheck(int cnt, int heapnum, int[] key, int[] iheap, int[] heap)
    {
	int cur, parent;

	for (cur=heapnum; cur>1; cur--) {
	    parent = cur/2;
	    if( key[heap[cur]] < key[heap[parent]] ) {
		System.out.println(
		    cnt+": key[heap["+cur+"]] = "+key[heap[cur]]+
		    ", key[heap["+parent+"]] = "+key[heap[parent]]);
	    }
	}
	for (cur=1; cur<=heapnum; cur++) {
		if( iheap[heap[cur]] != cur ) {
			System.out.println(
			    cnt+": heap["+cur+"] = "+heap[cur]+
			    ", iheap["+heap[cur]+"] = "+iheap[heap[cur]]);
		}
	}
    }

    static void lfcheck(int cnt, int m, int heapnum, 
	int[] locfil, int[] heap, int[][] nbrs, int[] degree)
    {
	int cur, deg, node, lf, k, nbr, nbr_deg, tag, kk;
	int[] node_nbrs, nbr_nbrs, iwork;

	iwork = new int[m];
	for (int i=0; i<m; i++) {iwork[i] = 0;}
	tag = 0;
	for (cur=1; cur<=heapnum; cur++) {
		node = heap[cur];
		deg = degree[node];
		lf = 0;
		node_nbrs = nbrs[node];
		for (k=0; k<deg; k++) {
			nbr = node_nbrs[k];
			nbr_nbrs = nbrs[nbr];
			nbr_deg  = degree[nbr];
			tag++;
			for (kk=0; kk<nbr_deg; kk++) {
				iwork[nbr_nbrs[kk]] = tag;
			}
			for (kk=k+1; kk<deg; kk++) {
				if (iwork[node_nbrs[kk]] != tag) lf++;
			}
		}
		if (lf != locfil[node])
			System.out.println(
			    Format.floating(4,0,cnt)+
			    ": node = "+Format.floating(4,0,node)+
			    " lf = "+Format.floating(4,0,lf)+
			    " locfil = "+Format.floating(4,0,locfil[node]));
	}

    }

    /* compute componentwise maximum of n-vector x */
    double maxv(double[] x, int n) 
    {
	int i;
	double maxv=0.0e0;

	for (i=0; i<n; i++) maxv = MAX(maxv, ABS(x[i]));

	return (maxv);
    }
}
